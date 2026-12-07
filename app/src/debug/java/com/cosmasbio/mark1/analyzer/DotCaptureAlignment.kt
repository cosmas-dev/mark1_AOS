package com.cosmasbio.mark1.analyzer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import kotlin.math.hypot

/** Maps the corners of the two membrane lanes into the model's reference coordinates. */
internal class DotCaptureAlignment private constructor(
    private val sourceToReference: Matrix,
    val referenceToSource: Matrix,
) {
    fun normalize(source: Bitmap): Bitmap {
        val normalized = Bitmap.createBitmap(
            DotPresenceAnalyzer.WIDTH, DotPresenceAnalyzer.HEIGHT, Bitmap.Config.ARGB_8888,
        )
        Canvas(normalized).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, sourceToReference, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return normalized
    }

    companion object {
        private val referenceCorners = floatArrayOf(266f, 113f, 487f, 113f, 487f, 650f, 266f, 650f)
        private val cornerError = "Select the corners around both lanes again, starting at the top left and moving clockwise."

        fun fromCorners(corners: List<Offset>): DotCaptureAlignment {
            require(corners.size == 4) { cornerError }
            for (index in corners.indices) {
                val a = corners[index]
                val b = corners[(index + 1) % 4]
                val c = corners[(index + 2) % 4]
                val ab = b - a
                val bc = c - b
                require(hypot(ab.x, ab.y) >= 24f && ab.x * bc.y - ab.y * bc.x > 0f) {
                    cornerError
                }
            }
            val sourceCorners = corners.flatMap { listOf(it.x, it.y) }.toFloatArray()
            val forward = Matrix()
            val inverse = Matrix()
            require(forward.setPolyToPoly(sourceCorners, 0, referenceCorners, 0, 4) &&
                forward.invert(inverse)) { cornerError }
            return DotCaptureAlignment(forward, inverse)
        }
    }
}
