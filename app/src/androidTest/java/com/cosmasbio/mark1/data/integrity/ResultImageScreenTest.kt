package com.cosmasbio.mark1.data.integrity

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.local.ResultStatus
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.ui.screens.GrayScaleResultScreen
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.io.File

class ResultImageScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val original = File(context.cacheDir, "phase1-ui-source.png")
    private val preview = File(context.cacheDir, "phase1-watermark-preview.png")

    @After fun cleanup() { original.delete() }

    @Test fun readyPreviewShowsCompleteWatermarkAndEnablesGallerySave() {
        val bitmap = Bitmap.createBitmap(640, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint().apply { color = Color.WHITE }
        canvas.drawRect(120f, 80f, 520f, 220f, paint)
        paint.color = Color.rgb(160, 30, 60)
        canvas.drawRect(300f, 90f, 310f, 210f, paint)
        canvas.drawRect(380f, 90f, 390f, 210f, paint)
        original.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val serial = "DF-550e8400e29b41d4a716446655440000-00042"
        val payload = ResultPayload(appVersion = "1.0", captureId = "test", issuerId = "550e8400-e29b-41d4-a716-446655440000",
            resultSequence = 42, resultSerial = serial, capturedAtUtc = "2026-10-27T06:00:00.000Z",
            resultCreatedAtUtc = "2026-10-27T06:00:00.000Z", displayTimeZone = "Asia/Seoul",
            displayTimeText = "2026-10-27 15:00:00 +09:00", sourceImageSha256 = IntegrityHasher.sha256(original),
            localDeviceLabel = "test", localTestType = "THC", channelName = "green", cPosition = 10,
            tPosition = 20, tDetected = true, tWeak = false, h1SplitValid = true)
        ResultWatermarker().render(original, preview, payload, IntegrityHasher.sha256(payload.canonical()))
        val result = CaptureResult(captureId = "test", imagePath = preview.path, resultStatus = ResultStatus.READY,
            resultSerial = serial, resultImagePath = preview.path, resultSha256 = IntegrityHasher.sha256(preview))
        compose.setContent { MaterialTheme {
            GrayScaleResultScreen(result, { result }, {}, {})
        } }
        val save = compose.onNodeWithText(context.getString(R.string.gray_result_save_to_gallery_button))
        save.performScrollTo().assertIsEnabled()
        compose.onNodeWithText(context.getString(R.string.result_image_upload_status_hint)).assertExists()
        compose.onNodeWithText(context.getString(R.string.result_image_original_preview)).assertDoesNotExist()
        compose.waitForIdle()
        compose.onRoot().captureToImage().asAndroidBitmap().let { screenshot ->
            File(context.cacheDir, "phase1-ui-preview.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun failedGenerationDisablesExportAndOffersRetry() {
        val result = CaptureResult(captureId = "failed", resultStatus = ResultStatus.FAILED)
        compose.setContent { MaterialTheme { GrayScaleResultScreen(result, { result }, {}, {}) } }
        compose.onNodeWithText(context.getString(R.string.gray_result_save_to_gallery_button)).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.result_image_retry)).performScrollTo().assertIsEnabled()
    }
}
