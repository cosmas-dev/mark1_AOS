package com.cosmasbio.mark1.analyzer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.cosmasbio.mark1.data.local.CaptureDao
import java.io.File

internal class DotStoredCaptureSource(
    private val captures: CaptureDao,
    private val captureDir: File,
) {
    data class Capture(val path: String, val bitmap: Bitmap)

    suspend fun forReport(
        currentImagePath: String?,
        ownerUserId: String?,
        includeUnowned: Boolean,
        previousPath: String?,
        accept: (Bitmap) -> Boolean = { true },
    ): Capture? = if (currentImagePath != null) {
        // A report must never silently substitute another person's saved image.
        open(currentImagePath, accept)
    } else {
        random(ownerUserId, includeUnowned, previousPath, accept)
    }

    suspend fun random(
        ownerUserId: String?,
        includeUnowned: Boolean,
        previousPath: String?,
        accept: (Bitmap) -> Boolean = { true },
    ): Capture? {
        val candidates = captures.readerImagePaths(ownerUserId, includeUnowned)
            .shuffled()
            .sortedBy { it == previousPath }
        for (path in candidates) {
            open(path, accept)?.let { return it }
        }
        return null
    }

    fun open(path: String, accept: (Bitmap) -> Boolean): Capture? {
        val file = File(path).canonicalFile
        if (file.parentFile != captureDir.canonicalFile || !file.isFile) return null
        val bitmap = decode(file) ?: return null
        if (accept(bitmap)) return Capture(path, bitmap)
        bitmap.recycle()
        return null
    }

    private fun decode(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 3072) {
            sampleSize *= 2
        }
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        })
    }
}
