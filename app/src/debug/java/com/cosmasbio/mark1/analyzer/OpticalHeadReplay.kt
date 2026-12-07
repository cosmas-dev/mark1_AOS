package com.cosmasbio.mark1.analyzer

import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.model.reading.ReadingResultV1
import org.json.JSONArray
import org.json.JSONObject
import org.tensorflow.lite.DataType
import org.tensorflow.lite.InterpreterApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Development adapter for the synthetic-optical-head/1 graph. Weights live in the test APK. */
internal class OpticalHeadReplay(bytes: ByteArray, val modelHash: String) : AutoCloseable {
    data class Lane(val tc: ReadingResultV1.Quantiles, val missingScore: Float)
    private val interpreter: InterpreterApi
    private val inputs: Array<Any>
    private val window = floats(448 * 448)
    private val tiles = floats(4 * 224 * 224)
    private val optical = floats(4)
    private val output = floats(8)

    init {
        require(IntegrityHasher.sha256(bytes.inputStream()) == modelHash)
        val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        model.put(bytes).rewind()
        interpreter = InterpreterApi.create(model, InterpreterApi.Options().setUseXNNPACK(false).setNumThreads(1))
        try {
            require(interpreter.inputTensorCount == 3 && interpreter.outputTensorCount == 1)
            inputs = Array(3) { i ->
                val tensor = interpreter.getInputTensor(i)
                require(tensor.dataType() == DataType.FLOAT32)
                when (tensor.shape().toList()) {
                    listOf(1,448,448,1) -> window
                    listOf(4,224,224,1) -> tiles
                    listOf(2,2) -> optical
                    else -> error("Unexpected input shape")
                }
            }
            require(inputs.any { it === window } && inputs.any { it === tiles } && inputs.any { it === optical })
            val result = interpreter.getOutputTensor(0)
            require(result.dataType() == DataType.FLOAT32 && result.shape().toList() == listOf(2,4))
        } catch (t: Throwable) {
            interpreter.close()
            throw t
        }
    }

    data class Replay(val lanes: List<Lane>, val explanationInput: JSONObject)

    /** Bridge S1 and S2 by identity; tiles follow lane IDs even for a reversed calibration layout. */
    fun runAligned(alignment: KitAlignment, result: PhotometryResult): Replay? {
        if (alignment !is KitAlignment.Aligned || result !is PhotometryResult.Measured) return null
        require(alignment.captureId == result.captureId && alignment.sourceSha256 == result.sourceSha256 &&
            alignment.profileVersion == result.alignmentVersion && result.methodVersion == PHOTOMETRY_METHOD_VERSION)
        require(result.lanes.size == 2)
        val ordered = listOf("L1", "L2").map { id -> result.lanes.single { it.lane == id } }
        val qc = ordered.map { it.qc }
        val centers = ordered.flatMap { listOf(it.control.center, it.test.center) }
        // S1 white correction can exceed 1. The image input saturates at white, S2 ratios stay intact.
        val gray = FloatArray(alignment.normalized.size) { i ->
            val v = alignment.normalized[i]
            require(v.isFinite() && v >= 0f)
            v.coerceAtMost(1f)
        }
        val lanes = run(gray, KitAlignment.WIDTH, KitAlignment.HEIGHT, centers, ordered.map { it.tc?.toFloat() })
        return Replay(lanes, headExplanationInput(alignment.sourceSha256, modelHash, lanes, qc))
    }

    // Grayscale normalized window, pixel-center nearest sampling, then L1.C/T and L2.C/T.
    fun run(gray: FloatArray, width: Int, height: Int, centers: List<SpotCenter>, ratios: List<Float?>): List<Lane> {
        require(width > 0 && height > 0 && gray.size.toLong() == width.toLong()*height)
        require(gray.all { it.isFinite() && it in 0f..1f })
        require(centers.size == 4 && centers.all { it.x in 64..width-64 && it.y in 64..height-64 })
        require(ratios.size == 2 && ratios.all { it == null || (it.isFinite() && it >= 0f) })
        window.clear()
        for (y in 0 until 448) {
            val base = sample(y,height,448)*width
            for (x in 0 until 448) window.putFloat(gray[base + sample(x,width,448)])
        }
        tiles.clear()
        for (spot in centers) for (y in 0 until 224) {
            val base = (spot.y-64+sample(y,128,224))*width + spot.x-64
            for (x in 0 until 224) tiles.putFloat(gray[base + sample(x,128,224)])
        }
        optical.clear()
        for (ratio in ratios) optical.putFloat(ratio ?: 0f).putFloat(if (ratio == null) 0f else 1f)
        window.rewind()
        tiles.rewind()
        optical.rewind()
        output.clear()
        interpreter.runForMultipleInputsOutputs(inputs, mapOf(0 to output))
        output.rewind()
        return List(2) {
            val q = ReadingResultV1.Quantiles(output.float.toDouble(),output.float.toDouble(),output.float.toDouble())
            val score = output.float
            require(q.p05 >= 0 && q.p05 <= q.p50 && q.p50 <= q.p95 && q.p95.isFinite() && score in 0f..1f)
            Lane(q,score)
        }
    }

    override fun close() = interpreter.close()

    companion object {
        private fun floats(n: Int) = ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder())
        private fun sample(i: Int, source: Int, target: Int) = ((2*i+1).toLong()*source/(2*target)).toInt()
    }
}

/** Code-only explanation input for replay. Actual visual embeddings require a selected encoder. */
internal fun headExplanationInput(imageHash: String, modelHash: String, lanes: List<OpticalHeadReplay.Lane>,
                                  deterministicQc: List<Set<PhotometryQc>>): JSONObject {
    require(lanes.size == 2 && deterministicQc.size == 2)
    val missing = lanes.map { it.missingScore >= .5f }
    val rows = JSONArray()
    val measurements = JSONArray()
    for (i in lanes.indices) {
        val id = "L${i+1}"
        val qc = deterministicQc[i].map { it.code }.toMutableSet()
        if (missing.all { it }) qc.add(PhotometryQc.BOTH_CONTROLS_MISSING.code)
        else if (missing[i]) qc.add(PhotometryQc.CONTROL_MISSING.code)
        measurements.put("L1_OPT.$id.C").put("L1_OPT.$id.T")
            .put(if (qc.isEmpty()) "H.$id.tc" else JSONObject.NULL).put("H.$id.qc")
        rows.put(JSONObject().put("lane",id).put("head_ref","H.$id")
            .put("band_ref",JSONObject.NULL)
            .put("qc_codes",JSONArray(qc.sorted()))
            .put("evidence",JSONArray(listOf("S.$id.C","S.$id.T"))))
    }
    return JSONObject().put("schema","synthetic-optical-explain-input/1")
        .put("image_sha256",imageHash).put("model_sha256",modelHash)
        .put("visual_refs",JSONArray(listOf("S.window","S.L1.C","S.L1.T","S.L2.C","S.L2.T")))
        .put("measurement_refs",measurements).put("lanes",rows)
}
