package com.cosmasbio.mark1.analyzer

import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.input.KitQr
import com.cosmasbio.mark1.data.input.KitInputException
import org.json.JSONObject
import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

internal fun testPhotometryCalibration(): PhotometryCalibration {
    val assets = InstrumentationRegistry.getInstrumentation().context.assets
    return assets.open("s2/photometry-calibration.json").bufferedReader().use {
        Json.decodeFromString<PhotometryCalibration>(it.readText())
    }
}

class LanePhotometryTest {
    private val native = NativeIvdAnalyzer()
    private val profile = testPhotometryCalibration()
    private val kit = KitQr("test", 1, 2, LocalDate.MIN, LocalDate.MAX, "test-panel", 1)
    private val pixels = FloatArray(814 * 933) { 0.75f }
    private val aligned = KitAlignment.Aligned("capture-06", "source-hash", "synthetic-1",
        doubleArrayOf(1.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0), pixels)
    private val left = profile.lanes[0]
    private val right = profile.lanes[1]
    private fun draw(center: SpotCenter, level: Float, radius: Int = 8, minRadius: Int = 0) {
        for (dy in -radius..radius) for (dx in -radius..radius) {
            if (dx*dx+dy*dy in minRadius*minRadius..radius*radius)
                pixels[(center.y+dy)*814+center.x+dx] = level
        }
    }

    private fun measured(calibration: PhotometryCalibration = profile) =
        native.measureLanes(aligned, kit, calibration) as PhotometryResult.Measured

    @Test fun integratedRatiosAreRepeatableAndBoundToTheirLanes() {
        draw(left.control, .25f)
        draw(left.test, .5f)
        draw(right.control, .5f)
        draw(right.test, .6875f)
        val result = measured()
        assertEquals(result, measured())
        assertEquals("source-hash", result.sourceSha256)
        assertEquals(197, result.lanes[0].control.area)
        assertEquals(98.5, result.lanes[0].control.integral, 0.0)
        assertEquals(0.5, result.lanes[0].tc!!, 0.0)
        assertEquals(0.25, result.lanes[1].tc!!, 0.0)
        assertTrue(result.lanes.all { it.qc.isEmpty() })
        assertEquals(result.lanes.reversed(), measured(profile.copy(lanes = profile.lanes.reversed())).lanes)
        draw(left.test, .75f)
        assertEquals(0.0, measured().lanes[0].tc!!, 0.0)
    }

    @Test fun eachSpotUsesItsOwnRingAndOnlyTheTotalIsClamped() {
        draw(left.control, .25f)
        draw(left.test, .375f)
        draw(left.test, .625f, 19, 13)
        assertEquals(.5, measured().lanes[0].tc!!, 0.0)
        draw(left.test, .625f)
        pixels[left.test.y*814+left.test.x-1] = .75f
        pixels[left.test.y*814+left.test.x+1] = .5f
        assertEquals(0.0, measured().lanes[0].test.integral, 0.0)
    }

    @Test fun missingAndWeakControlsSuppressOnlyAffectedRatios() {
        val both = measured()
        assertTrue(both.lanes.all { it.tc == null && it.qc == setOf(PhotometryQc.BOTH_CONTROLS_MISSING) })
        draw(right.control, .5f)
        val one = measured().lanes
        assertNull(one[0].tc)
        assertEquals(setOf(PhotometryQc.CONTROL_MISSING), one[0].qc)
        assertEquals(0.0, one[1].tc!!, 0.0)
        draw(left.control, .71875f)
        val weak = measured().lanes[0]
        assertNull(weak.tc)
        assertEquals(setOf(PhotometryQc.LOW_CONTROL), weak.qc)
    }

    @Test fun backgroundAndBubbleSuspicionCanCoexist() {
        draw(left.control, .25f)
        draw(right.control, .5f)
        draw(left.test, 1f, 2)
        for (x in left.control.x-19..left.control.x+19) {
            for (y in left.control.y-19..left.control.y) {
                val r2 = (x-left.control.x)*(x-left.control.x)+(y-left.control.y)*(y-left.control.y)
                if (r2 in 169..361) pixels[y*814+x] = .5f
            }
        }
        val lanes = measured().lanes
        assertEquals(setOf(PhotometryQc.BUBBLE, PhotometryQc.BACKGROUND), lanes[0].qc)
        assertEquals(13, lanes[0].test.bubblePixels)
        assertTrue(lanes[0].control.backgroundSd > profile.maxBackgroundSd)
        assertNull(lanes[0].tc)
        assertTrue(lanes[1].qc.isEmpty())
        draw(left.test, .75f)
        draw(left.test.copy(x = left.test.x+7), 1f, 2)
        assertFalse(PhotometryQc.BUBBLE in measured().lanes[0].qc)
    }

    @Test fun missingMismatchedOrMalformedCalibrationCannotProduceMeasurements() {
        val noCal = PhotometryResult.Held(PhotometryResult.Hold.NO_CALIBRATION)
        for (candidate in listOf(null, profile.copy(lot = 4), profile.copy(panel = "other"),
            profile.copy(calibrationId = 7), profile.copy(alignmentVersion = "other")))
            assertEquals(noCal, native.measureLanes(aligned, kit, candidate))
        for (candidate in listOf(profile.copy(radii = SamplingRadii(8, 8, 19)),
            profile.copy(lanes = listOf(left, right.copy(test = left.control))),
            profile.copy(lanes = listOf(left, right.copy(test = SpotCenter(-1, 0)))),
            profile.copy(maxBackgroundSd = Double.NaN)))
            assertEquals(PhotometryResult.Held(PhotometryResult.Hold.INVALID_CALIBRATION),
                native.measureLanes(aligned, kit, candidate))
    }

    @Test fun calibrationBoundariesAreExplicitAndBlankBackgroundIsHeld() {
        val limits = profile.copy(absentControlContrast = .03125, minControlContrast = .125)
        draw(left.control, .71875f) // exactly the absent threshold
        draw(right.control, .625f) // exactly the usable threshold
        val lanes = measured(limits).lanes
        assertEquals(setOf(PhotometryQc.CONTROL_MISSING), lanes[0].qc)
        assertEquals(0.0, lanes[1].tc!!, 0.0)
        draw(right.test, 0f, 19, 13)
        assertEquals(setOf(PhotometryQc.BACKGROUND), measured(limits).lanes[1].qc)
    }

    @Test fun savedQrRetainsItsLotAndIssuanceChecksOnReopenAfterExpiry() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val wire = assets.open("s0/vectors.json").bufferedReader().use { JSONObject(it.readText()).getString("valid") }
        val savedKit = KitQr.decodeCaptured(wire, true)
        assertEquals(savedKit, KitQr.parse(wire, savedKit.expires, true))
        assertEquals(KitInputException.Reason.EXPIRED,
            assertThrows(KitInputException::class.java) { KitQr.parse(wire, savedKit.expires.plusDays(1), true) }.reason)
        assertEquals(KitInputException.Reason.UNKNOWN_LAYOUT,
            assertThrows(KitInputException::class.java) { KitQr.decodeCaptured(wire, false) }.reason)
    }

    @Test fun alignmentFailureAndNonfinitePixelsStopTheCapture() {
        val held = native.measureLanes(KitAlignment.Held(KitAlignment.Reason.MISSING_ANCHOR), kit, profile)
            as PhotometryResult.Held
        assertEquals(KitAlignment.Reason.MISSING_ANCHOR, held.upstream)
        assertEquals(setOf(PhotometryQc.CAPTURE), held.qc)
        pixels[0] = Float.NaN
        assertEquals(PhotometryResult.Held(PhotometryResult.Hold.INVALID_IMAGE, qc = setOf(PhotometryQc.CAPTURE)),
            native.measureLanes(aligned, kit, profile))
    }
}
