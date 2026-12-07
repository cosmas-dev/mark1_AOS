package com.cosmasbio.mark1.analyzer

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil

class OpticalHeadReplayTest {
    private val test = InstrumentationRegistry.getInstrumentation()
    private val golden = JSONObject(test.context.assets.open("head10/golden.json").bufferedReader().use { it.readText() })
    private val model = test.context.assets.open("head10/synthetic-head.tflite").use { it.readBytes() }
    private val centers = golden.getJSONArray("centers").let { array ->
        List(4) { i -> array.getJSONArray(i).let { SpotCenter(it.getInt(0),it.getInt(1)) } }
    }

    // Optical proxy used only on the historical synthetic source, without a kit calibration.
    private fun ratios(gray: FloatArray, width: Int): List<Float?> {
        val contrast = centers.map { center ->
            var disk = 0.0
            var ring = 0.0
            var nDisk = 0
            var nRing = 0
            for (y in -45..45) for (x in -45..45) {
                val r = x*x+y*y
                val pixel = gray[(center.y+y)*width+center.x+x].toDouble()
                if (r <= 900) { disk += pixel; nDisk++ }
                if (r in 1600..2025) { ring += pixel; nRing++ }
            }
            (ring/nRing-disk/nDisk).coerceAtLeast(0.0)
        }
        return listOf(0,2).map { i -> if (contrast[i]>0) (contrast[i+1]/contrast[i]).toFloat() else null }
    }

    @Test fun rejectInvalidModelAndPreserveUpstreamQc() {
        assertThrows(IllegalArgumentException::class.java) { OpticalHeadReplay(model, "wrong") }
        val q = com.cosmasbio.mark1.model.reading.ReadingResultV1.Quantiles(0.0,0.1,0.2)
        val lanes = List(2) { OpticalHeadReplay.Lane(q,0.1f) }
        val packet = headExplanationInput("source","model",lanes,listOf(setOf(PhotometryQc.BUBBLE),emptySet()))
        assertEquals("INV-BUBBLE", packet.getJSONArray("lanes").getJSONObject(0).getJSONArray("qc_codes").getString(0))
        assertFalse(packet.toString().contains("0.1"))
        OpticalHeadReplay(model,golden.getString("model_sha256")).use {
            assertThrows(IllegalArgumentException::class.java) { it.run(floatArrayOf(Float.NaN),1,1,centers,listOf(null,0f)) }
        }
    }

    @Test fun bridgeChecksSourceAndOrdersLanesBeforeSelectingEvidence() {
        val hash = "a".repeat(64)
        val aligned = KitAlignment.Aligned("sample",hash,"align",DoubleArray(9),
            FloatArray(KitAlignment.WIDTH * KitAlignment.HEIGHT) { .5f })
        fun spot(i: Int) = SpotMeasurement(centers[i],12.0,10,.8,.05,0)
        val l1 = LaneMeasurement("L1","A",spot(0),spot(1),null,setOf(PhotometryQc.BUBBLE))
        val l2 = LaneMeasurement("L2","B",spot(2),spot(3),.7,emptySet())
        val result = PhotometryResult.Measured("sample",hash,1,2,"panel",1,"cal","align",
            SamplingRadii(30,40,45),listOf(l2,l1))
        OpticalHeadReplay(model,golden.getString("model_sha256")).use { head ->
            assertNull(head.runAligned(KitAlignment.Held(KitAlignment.Reason.NO_PROFILE),result))
            assertNull(head.runAligned(aligned,PhotometryResult.Held(PhotometryResult.Hold.NO_CALIBRATION)))
            assertThrows(IllegalArgumentException::class.java) {
                head.runAligned(aligned,result.copy(sourceSha256="b".repeat(64)))
            }
            val observed = requireNotNull(head.runAligned(aligned,result))
            assertEquals(head.run(aligned.normalized,KitAlignment.WIDTH,KitAlignment.HEIGHT,centers,listOf(null,.7f)),observed.lanes)
            val packet = observed.explanationInput
            assertEquals(5,packet.getJSONArray("visual_refs").length())
            assertEquals(8,packet.getJSONArray("measurement_refs").length())
            assertTrue(packet.getJSONArray("measurement_refs").isNull(2))
            val first = packet.getJSONArray("lanes").getJSONObject(0)
            assertEquals("H.L1", first.getString("head_ref"))
            assertTrue(first.isNull("band_ref"))
            assertTrue(first.getJSONArray("qc_codes").toString().contains("INV-BUBBLE"))
        }
    }

    @Test fun compareReferenceAndConvertedOutputs() {
        val expanded = InstrumentationRegistry.getArguments().getString("head10Full") == "true"
        val rows = golden.getJSONArray("cases")
        val modelHash = golden.getString("model_sha256")
        val cache = File(test.targetContext.cacheDir,"head10")
        val times = mutableListOf<Double>()
        var maximum = 0.0
        val start = SystemClock.elapsedRealtimeNanos()
        OpticalHeadReplay(model,modelHash).use { head ->
            val loadMs = (SystemClock.elapsedRealtimeNanos()-start)/1e6
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val isTest = row.getString("split")=="test"
                if (expanded != isTest) continue
                val id = row.getString("id")
                val png = when {
                    expanded -> File(cache,"$id.png").readBytes()
                    id=="D0382" -> test.targetContext.assets.open("dot/sample.png").use { it.readBytes() }
                    else -> test.context.assets.open("four_spot/$id.png").use { it.readBytes() }
                }
                val begin = SystemClock.elapsedRealtimeNanos()
                val imageHash = IntegrityHasher.sha256(png.inputStream())
                val bitmap = requireNotNull(BitmapFactory.decodeByteArray(png,0,png.size))
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w*h)
                try { bitmap.getPixels(pixels,0,w,0,0,w,h) } finally { bitmap.recycle() }
                val gray = FloatArray(pixels.size) { k ->
                    val p = pixels[k]
                    ((77*(p ushr 16 and 255)+150*(p ushr 8 and 255)+29*(p and 255)+128) ushr 8) / 255f
                }
                val lanes = head.run(gray,w,h,centers,ratios(gray,w))
                val packet = headExplanationInput(imageHash,modelHash,lanes,listOf(emptySet(),emptySet()))
                times.add((SystemClock.elapsedRealtimeNanos()-begin)/1e6)
                assertEquals(row.getString("sha256"), imageHash)
                for ((j,lane) in lanes.withIndex()) {
                    val values = listOf(lane.tc.p05,lane.tc.p50,lane.tc.p95,lane.missingScore.toDouble())
                    val expected = row.getJSONArray("expected").getJSONArray(j)
                    values.forEachIndexed { k,v -> maximum = maxOf(maximum,abs(expected.getDouble(k)-v)) }
                    val codes = packet.getJSONArray("lanes").getJSONObject(j).getJSONArray("qc_codes")
                    assertEquals(if (row.getJSONArray("qc").isNull(j)) "[]" else
                        JSONArray(listOf(row.getJSONArray("qc").getString(j))).toString(),codes.toString())
                    val bin = when {
                        codes.length()>0 -> "INVALID"
                        lane.tc.p50<0.25 -> "LOW"
                        lane.tc.p50<0.75 -> "MID"
                        else -> "HIGH"
                    }
                    assertEquals("$id/L${j+1}",row.getJSONArray("bins").getString(j),bin)
                }
            }
            assertEquals(if (expanded) 50 else 3,times.size)
            assertTrue("maximum absolute output difference $maximum",maximum<=1e-4)
            if (expanded) {
                val rss = File("/proc/self/status").readLines().single { it.startsWith("VmHWM:") }
                val report = JSONObject().put("images",times.size).put("model_sha256",modelHash)
                    .put("max_abs",maximum).put("model_load_ms",loadMs)
                    .put("pipeline_p95_ms",times.sorted()[ceil(.95*times.size).toInt()-1])
                    .put("process_vm_hwm",rss.substringAfter(':').trim()).put("elapsed_ms",JSONArray(times))
                File(cache,"results.json").writeText(report.toString(2))
            }
        }
    }
}
