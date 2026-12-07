package com.cosmasbio.mark1.analyzer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint

/** Draws markers in the aligned reference image's pixel coordinates. */
internal object DotDetectionOverlay {
    private val windowColor = Color.rgb(53, 205, 255)
    private val laneColor = Color.rgb(71, 232, 158)
    private val testColor = Color.rgb(255, 177, 73)
    private const val SPOT_RADIUS = 32f

    fun render(
        source: Bitmap,
        calls: List<DotPresenceAnalyzer.Call>,
        referenceToSource: Matrix = Matrix(),
    ): Bitmap {
        val annotated = checkNotNull(source.copy(Bitmap.Config.ARGB_8888, true))
        val canvas = Canvas(annotated).apply { concat(referenceToSource) }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 25f
            textAlign = Paint.Align.CENTER
            strokeWidth = 5f
            strokeJoin = Paint.Join.ROUND
        }

        stroke.color = windowColor
        canvas.drawRect(112f, 70f, 603f, 719f, stroke)
        val windowLabel = "Result window"
        label(canvas, text, windowLabel, 124f + text.measureText(windowLabel) / 2f, 103f, windowColor)
        stroke.color = laneColor
        canvas.drawRect(266f, 113f, 366f, 650f, stroke)
        canvas.drawRect(389f, 113f, 487f, 650f, stroke)

        for (call in calls) {
            if (!call.present) continue
            val spot = call.spot
            val color = if (spot.isControl) windowColor else testColor
            stroke.color = Color.rgb(23, 30, 36)
            stroke.strokeWidth = 7f
            canvas.drawCircle(spot.centerX, spot.centerY, SPOT_RADIUS, stroke)
            stroke.color = color
            stroke.strokeWidth = 4f
            canvas.drawCircle(spot.centerX, spot.centerY, SPOT_RADIUS, stroke)
            label(canvas, text, spot.label, spot.centerX, spot.centerY - 42f, color)
        }
        return annotated
    }

    private fun label(canvas: Canvas, text: Paint, value: String, x: Float, y: Float, color: Int) {
        text.style = Paint.Style.STROKE
        text.color = Color.rgb(23, 30, 36)
        canvas.drawText(value, x, y, text)
        text.style = Paint.Style.FILL
        text.color = color
        canvas.drawText(value, x, y, text)
    }
}
