package com.cosmasbio.mark1.analyzer

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.input.ReaderInput
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in replay of externally supplied reference photographs. Does not create exam records. */
class PhysicalBaselineReplayTest {
    @Test fun replay() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("baselineReplay") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "baseline09")
        val files = requireNotNull(dir.listFiles()).filter { it.extension.lowercase() in setOf("jpg", "jpeg", "png") }
        require(files.isNotEmpty())
        val rows = JSONArray()
        val output = File(dir, "native-output").apply { mkdirs() }
        val nativeAnalyzer = NativeIvdAnalyzer()
        val repo = IvdAnalyzerRepository(nativeAnalyzer)
        for (file in files.sortedBy { it.name }) {
            val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path))
            val bytes = file.readBytes()
            val hash = IntegrityHasher.sha256(bytes.inputStream())
            val row = JSONObject().put("file", file.name).put("sha256", hash)
            val format = when {
                bytes.take(2) == listOf(0xff.toByte(), 0xd8.toByte()) -> "JPEG"
                bytes.take(4) == listOf(0x89.toByte(), 0x50.toByte(), 0x4e.toByte(), 0x47.toByte()) -> "PNG"
                else -> error("Unsupported input")
            }
            val input = ReaderInput(hash, hash, byteArrayOf(), hash, format, bitmap.width, bitmap.height,
                bytes.size, 0, "UNKNOWN", "UNVERIFIED", "UNVERIFIED_FRAME", null, null, "")
            try {
                row.put("width", bitmap.width).put("height", bitmap.height)
                row.put("b1_frame_matches", DotReferenceFrame.matches(bitmap))
            } finally { bitmap.recycle() }
            val native = nativeAnalyzer.analyze(file.path, output.path)
            val channels = native.optJSONObject("channels")
            if (channels != null) row.put("b0_channels", channels)
            else row.put("b0_error", native.getString("error"))
            val result = repo.measureKit(input, { error("No verified kit mapping supplied") }) { bytes }
            require(result is PhotometryResult.Held)
            row.put("b2_hold", result.upstream?.name ?: result.reason.name)
            rows.put(row)
        }
        File(dir, "replay.json").writeText(rows.toString(2))
    }
}
