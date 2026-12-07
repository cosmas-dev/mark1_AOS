package com.cosmasbio.mark1.data.integrity

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil

class ResultWatermarker {
    /** Writes a temporary PNG. The caller publishes the file only after this completes. */
    fun render(source: File, output: File, payload: ResultPayload, payloadHash: String) {
        require(payload.rendererVersion == 1) { "Unsupported result renderer" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        require(width in 32..8192 && height in 1..8192 && width.toLong() * height <= 16_777_216) { "Unsupported image dimensions" }
        val textSize = (width / 42f).coerceIn(8f, 48f)
        val padding = (textSize * 0.8f).toInt().coerceAtLeast(4)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            typeface = Typeface.MONOSPACE
        }
        val lines = listOf("D-FREE", payload.resultSerial, payload.displayTimeText, "SHA ${payloadHash.take(12)}")
            .flatMap { wrap(it, paint, (width - 2 * padding).toFloat()) }
        val lineHeight = ceil(paint.fontSpacing * 1.15f).toInt()
        val bandHeight = 2 * padding + lineHeight * lines.size
        require(height + bandHeight <= 8192 && width.toLong() * (height + bandHeight) <= 16_777_216) { "Result image exceeds server dimensions" }
        val estimate = width.toLong() * height * 4 + width.toLong() * (height + bandHeight) * 4
        require(estimate <= minOf(96L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 3)) {
            "Image exceeds result rendering memory limit"
        }
        val original = requireNotNull(BitmapFactory.decodeFile(source.path,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })) { "Cannot decode image" }
        try {
            val result = Bitmap.createBitmap(width, height + bandHeight, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(result)
                canvas.drawColor(Color.BLACK)
                canvas.drawBitmap(original, 0f, 0f, null)
                lines.forEachIndexed { index, line ->
                    canvas.drawText(line, padding.toFloat(), height + padding - paint.fontMetrics.ascent + index * lineHeight, paint)
                }
                FileOutputStream(output).use {
                    check(result.compress(Bitmap.CompressFormat.PNG, 100, it)) { "PNG encoding failed" }
                    it.fd.sync()
                }
            } finally {
                result.recycle()
            }
        } finally {
            original.recycle()
        }
    }

    private fun wrap(text: String, paint: Paint, availableWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        var remaining = text
        while (remaining.isNotEmpty()) {
            val count = paint.breakText(remaining, true, availableWidth, null).coerceAtLeast(1)
            lines += remaining.take(count)
            remaining = remaining.drop(count)
        }
        return lines
    }
}
