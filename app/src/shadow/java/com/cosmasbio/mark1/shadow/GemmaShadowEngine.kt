package com.cosmasbio.mark1.shadow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import java.io.File

/** Frozen, synthetic shadow benchmark. Call on a worker thread with global, L1.C/T, L2.C/T views. */
internal object GemmaShadowEngine {
    val modelDigests = mapOf(
        "base-Q4_K_M.gguf" to "705966b392a5499acd347fad998d155a294a22a6b9c511d88202ce5ac064e06e",
        "mmproj-q8.gguf" to "9d5142c67573c1d63c297861d7feccbb28299c001284765f621361e178b10358",
        "explain-lora.gguf" to "ef4565daf2beb1370a3051e6dce271d14a8a61f52efcc762deb3a62bca6ff90e"
    )

    fun modelDirectory(context: Context) = File(context.noBackupFilesDir, "gemma-explain-v1")

    @Synchronized
    fun generate(context: Context, views: List<Bitmap>, instruction: String): String {
        check(Looper.myLooper() != Looper.getMainLooper())
        require(views.size == 5 && instruction.isNotBlank() && instruction.length <= 8192)
        val rgbViews = Array(views.size) { i ->
            val size = if (i == 0) 448 else 224
            val image = views[i]
            require(image.width == size && image.height == size)
            val pixels = IntArray(size * size)
            image.getPixels(pixels, 0, size, 0, 0, size, size)
            ByteArray(pixels.size * 3).also { rgb ->
                pixels.forEachIndexed { index, color ->
                    rgb[index * 3] = Color.red(color).toByte()
                    rgb[index * 3 + 1] = Color.green(color).toByte()
                    rgb[index * 3 + 2] = Color.blue(color).toByte()
                }
            }
        }
        val root = modelDirectory(context)
        for ((name, expected) in modelDigests) {
            val file = File(root, name)
            if (!file.isFile) throw Reject(Reason.MISSING)
            if (IntegrityHasher.sha256(file) != expected) throw Reject(Reason.SIGNATURE)
        }
        try {
            System.loadLibrary("reading_gemma")
            return generateNative(root.absolutePath.encodeToByteArray(), instruction.encodeToByteArray(), rgbViews)
                .decodeToString(throwOnInvalidSequence = true)
        } catch (_: UnsatisfiedLinkError) {
            throw Reject(Reason.ENGINE)
        }
    }

    private external fun generateNative(root: ByteArray, instruction: ByteArray, views: Array<ByteArray>): ByteArray
}
