package com.cosmasbio.mark1.analyzer

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.os.Build
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.cosmasbio.mark1.BuildConfig
import org.tensorflow.lite.InterpreterApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.floor

/** Contract for the frozen seed-22 four-spot INT8 model. */
internal object DotPresenceAnalyzer {
    const val WIDTH = 820
    const val HEIGHT = 768

    private const val PATCH = 96
    private const val MODEL = "dot/selected_int8.tflite"
    private const val THRESHOLD = 0.9340562419460939
    private const val INPUT_SCALE = 0.002875817008316517
    private const val INPUT_ZERO_POINT = -128
    private const val PRESENCE_SCALE = 1.467821717262268
    private const val PRESENCE_ZERO_POINT = -125

    enum class Spot(val label: String, val centerX: Float, val centerY: Float, val isControl: Boolean) {
        LEFT_C("Left C", 316.2f, 292.4f, true),
        LEFT_T("Left T", 316.1f, 473.0f, false),
        RIGHT_C("Right C", 438.4f, 292.4f, true),
        RIGHT_T("Right T", 438.9f, 473.2f, false);

        val x: Int = floor(centerX - 47f).toInt()
        val y: Int = floor(centerY - 47f).toInt()
    }

    data class Call(val spot: Spot, val score: Double) {
        val present: Boolean get() = score >= THRESHOLD
    }

    fun analyze(assets: AssetManager, bitmap: Bitmap): List<Call> {
        require(bitmap.width == WIDTH && bitmap.height == HEIGHT) {
            "Select an aligned 820 × 768 four-spot image."
        }

        // ARM emulator CPU feature reporting can advertise SME instructions it cannot execute.
        // Use the same quantized model without XNNPACK for the emulator-only demo.
        if (BuildConfig.OFFLINE_DEMO && Build.HARDWARE in setOf("ranchu", "goldfish")) {
            return analyzeEmulator(assets, bitmap)
        }

        CompiledModel.create(assets, MODEL, CompiledModel.Options(Accelerator.CPU)).use { model ->
            val inputs = model.createInputBuffers()
            try {
                val outputs = model.createOutputBuffers()
                try {
                    // The center tensor is length 2. Use only the validated presence tensor.
                    val presence = outputs.single { it.readInt8().size == 1 }
                    val pixels = IntArray(PATCH * PATCH)
                    val patch = ByteArray(pixels.size * 3)
                    return Spot.entries.map { spot ->
                        bitmap.getPixels(pixels, 0, PATCH, spot.x, spot.y, PATCH, PATCH)
                        pixels.forEachIndexed { index, pixel ->
                            val offset = index * 3
                            patch[offset] = inputCode((pixel shr 16) and 0xff)
                            patch[offset + 1] = inputCode((pixel shr 8) and 0xff)
                            patch[offset + 2] = inputCode(pixel and 0xff)
                        }
                        inputs.single().writeInt8(patch)
                        model.run(inputs, outputs)
                        val code = presence.readInt8().single().toInt()
                        val logit = ((code - PRESENCE_ZERO_POINT) * PRESENCE_SCALE).toFloat()
                        Call(spot, 1.0 / (1.0 + exp(-logit.toDouble())))
                    }
                } finally {
                    outputs.forEach { it.close() }
                }
            } finally {
                inputs.forEach { it.close() }
            }
        }
    }

    private fun analyzeEmulator(assets: AssetManager, bitmap: Bitmap): List<Call> {
        val modelBytes = assets.open(MODEL).use { it.readBytes() }
        val modelBuffer = ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder())
            .apply { put(modelBytes); rewind() }
        return InterpreterApi.create(modelBuffer, InterpreterApi.Options().setUseXNNPACK(false).setNumThreads(1)).use { model ->
            val input = ByteBuffer.allocateDirect(PATCH * PATCH * 3).order(ByteOrder.nativeOrder())
            val outputs = (0 until model.outputTensorCount).associateWith { index ->
                ByteBuffer.allocateDirect(model.getOutputTensor(index).numBytes()).order(ByteOrder.nativeOrder())
            }
            val presence = outputs.entries.single { it.value.capacity() == 1 }.value
            val pixels = IntArray(PATCH * PATCH)
            Spot.entries.map { spot ->
                bitmap.getPixels(pixels, 0, PATCH, spot.x, spot.y, PATCH, PATCH)
                input.clear()
                pixels.forEach { pixel ->
                    input.put(inputCode((pixel shr 16) and 0xff))
                    input.put(inputCode((pixel shr 8) and 0xff))
                    input.put(inputCode(pixel and 0xff))
                }
                input.rewind()
                outputs.values.forEach { it.clear() }
                model.runForMultipleInputsOutputs(arrayOf(input), outputs)
                val logit = ((presence.get(0).toInt() - PRESENCE_ZERO_POINT) * PRESENCE_SCALE).toFloat()
                Call(spot, 1.0 / (1.0 + exp(-logit.toDouble())))
            }
        }
    }

    private fun inputCode(channel: Int): Byte =
        (floor(channel / 255.0 / INPUT_SCALE + 0.5).toInt() + INPUT_ZERO_POINT)
            .coerceIn(-128, 127)
            .toByte()
}
