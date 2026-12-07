package com.cosmasbio.mark1.analyzer

import android.graphics.Bitmap
import java.security.MessageDigest

/** Verifies the aligned synthetic frame using RGB pixels outside the four model crops. */
internal object DotReferenceFrame {
    private const val PATCH = 96
    private const val FRAME_SHA256 = "06ef6122f52ba83db4b41a1c9ec977426d99f1214c86095b1084ea4d1a0fc399"

    fun matches(bitmap: Bitmap): Boolean {
        val width = bitmap.width
        val height = bitmap.height
        if (width != DotPresenceAnalyzer.WIDTH || height != DotPresenceAnalyzer.HEIGHT) return false

        val digest = MessageDigest.getInstance("SHA-256")
        val pixels = IntArray(width)
        val rgb = ByteArray(width * 3)
        val spots = DotPresenceAnalyzer.Spot.entries
        for (y in 0 until height) {
            val excluded = spots.filter { y >= it.y && y < it.y + PATCH }
            bitmap.getPixels(pixels, 0, width, 0, y, width, 1)
            var offset = 0
            for (x in 0 until width) {
                if (excluded.any { x >= it.x && x < it.x + PATCH }) continue
                val pixel = pixels[x]
                rgb[offset++] = (pixel shr 16).toByte()
                rgb[offset++] = (pixel shr 8).toByte()
                rgb[offset++] = pixel.toByte()
            }
            digest.update(rgb, 0, offset)
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        return hash == FRAME_SHA256
    }
}
