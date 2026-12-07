package com.cosmasbio.mark1.data.demo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.model.AnalysisReport
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.model.TestDraft
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Deterministic UI fixture; never represents a real capture or diagnostic result. */
object OfflineDemo {
    const val DEVICE_ID = "DEMO-NO-READER"
    suspend fun capture(context: Context, draft: TestDraft): CaptureResult = withContext(Dispatchers.IO) {
        check(BuildConfig.DEBUG && ((BuildConfig.OFFLINE_DEMO && BuildConfig.READER_TEST_MODE) || BuildConfig.SKIP_DEVICE_CONNECTION))
        val id = UUID.randomUUID().toString()
        val file = File(File(context.filesDir, "captures").apply { mkdirs() }, "$id.png")
        val bitmap = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(Color.rgb(225, 233, 240))
            paint.color = Color.WHITE
            canvas.drawRoundRect(145f, 120f, 335f, 530f, 24f, 24f, paint)
            paint.color = Color.rgb(176, 70, 115)
            canvas.drawRect(180f, 265f, 300f, 280f, paint)
            canvas.drawRect(180f, 355f, 300f, 367f, paint)
            paint.color = Color.DKGRAY
            paint.textSize = 24f
            canvas.drawText("DEMO - NOT A REAL TEST", 65f, 65f, paint)
            canvas.drawText("C", 155f, 280f, paint)
            canvas.drawText("T", 155f, 370f, paint)
            canvas.drawText("SIMULATED IMAGE", 120f, 585f, paint)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { bitmap.recycle() }
        CaptureResult(
            imagePath = file.path, name = draft.name, type = draft.type, info = draft.info,
            captureId = id, imageSha256 = IntegrityHasher.sha256(file), capturedAtMillis = System.currentTimeMillis(),
            analysis = AnalysisReport(rawJson = "{\"demo\":true,\"not_for_diagnosis\":true}",
                imagePath = file.path, imageWidth = 480, imageHeight = 640,
                roiX = 180, roiY = 240, roiW = 120, roiH = 160, channelName = "DEMO",
                cPosition = 32, cSnr = 12.0, tPosition = 120, tSnr = 6.0, tDetected = true, numPeaks = 2)
        )
    }
}
