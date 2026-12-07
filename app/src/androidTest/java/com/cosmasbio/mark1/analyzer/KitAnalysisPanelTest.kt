package com.cosmasbio.mark1.analyzer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.ui.screens.ReportResultScreen
import com.cosmasbio.mark1.ui.screens.storedKitResults
import com.cosmasbio.mark1.ui.theme.DesignScale
import com.cosmasbio.mark1.ui.theme.IotAppTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class KitAnalysisPanelTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun capture(): CaptureResult {
        val file = File(context.cacheDir, "kit-panel-D0080.png")
        instrumentation.context.assets.open("four_spot/D0080.png").use { source -> file.outputStream().use { source.copyTo(it) } }
        val bitmap = BitmapFactory.decodeFile(file.path)
        val calls = try { DotPresenceAnalyzer.analyze(context.assets, bitmap) } finally { bitmap.recycle() }
        return CaptureResult(imagePath = file.path, captureId = "kit-panel-D0080", name = "Taylor Reed",
            imageSha256 = IntegrityHasher.sha256(file), capturedAtMillis = 1795518660000,
            analysis = DotDatasetSeeder.report(file.path, null, "D0080", calls))
    }

    @Test fun expandsSavedModelResultsAndResetsForAnotherCapture() {
        val capture = capture()
        val current = mutableStateOf(capture)
        var actions = 0
        compose.mainClock.autoAdvance = true
        compose.setContent { IotAppTheme { DesignScale {
            ReportResultScreen("Taylor Reed", current.value, {}, {}, { actions++ }, {}, {})
        } } }
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithTag("kitAnalysisImage").assertDoesNotExist()
        compose.onNodeWithText("Kit analysis").assertIsDisplayed()
        val cancelBounds = compose.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot
        val restartBounds = compose.onNodeWithText("Restart").fetchSemanticsNode().boundsInRoot
        saveScreenshot("kit-report-collapsed.png")

        compose.onNodeWithTag("kitAnalysisToggle").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(10000) {
            compose.mainClock.advanceTimeBy(100)
            compose.onAllNodesWithTag("kitAnalysisImage").fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Right lane").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Left lane").assertIsDisplayed()
        compose.onAllNodesWithText("Present").assertCountEquals(2)
        compose.onAllNodesWithText("Absent").assertCountEquals(2)
        for (result in checkNotNull(storedKitResults(capture, 820, 768))) {
            compose.onAllNodesWithText(String.format(java.util.Locale.ROOT, "%.4f", result.score)).fetchSemanticsNodes().also { assertTrue(it.isNotEmpty()) }
        }
        saveScreenshot("kit-report-expanded.png")
        compose.onNodeWithText("Control Center").performScrollTo()
        assertTrue(compose.onNodeWithTag("kitAnalysisPanel").fetchSemanticsNode().boundsInRoot.bottom <=
            compose.onNodeWithText("Control Center").fetchSemanticsNode().boundsInRoot.top)
        assertEquals(cancelBounds, compose.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot)
        assertEquals(restartBounds, compose.onNodeWithText("Restart").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("kitAnalysisToggle").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("kitAnalysisImage").assertDoesNotExist()
        compose.onNodeWithTag("kitAnalysisToggle").performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle { current.value = CaptureResult(captureId = "missing", imagePath = "/missing.png") }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("kitAnalysisImage").assertDoesNotExist()
        compose.onNodeWithTag("kitAnalysisToggle").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitUntil(10000) {
            compose.mainClock.advanceTimeBy(100)
            compose.onAllNodesWithText("The image for this test is unavailable.").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("Present").assertCountEquals(0)
        assertEquals(0, actions)
    }

    @Test fun rejectsMismatchedAndIncompleteStoredAnalysis() {
        val c = capture()
        val a = checkNotNull(c.analysis)
        assertNotNull(storedKitResults(c, 820, 768))
        assertNull(storedKitResults(c, 1640, 1536))
        assertNull(storedKitResults(c.copy(analysis = a.copy(imagePath = "/other-capture.png")), 820, 768))
        assertNull(storedKitResults(c.copy(analysis = a.copy(channelName = "green")), 820, 768))
        assertNull(storedKitResults(c.copy(analysis = a.copy(rawJson = "{\"spots\":[]}")), 820, 768))
        assertNull(storedKitResults(c.copy(analysis = a.copy(rawJson = "invalid")), 820, 768))
    }

    private fun savePanel(name: String) {
        compose.onNodeWithTag("kitAnalysisPanel").captureToImage().asAndroidBitmap().let { image ->
            File(context.cacheDir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun saveScreenshot(name: String) {
        compose.onRoot().captureToImage().asAndroidBitmap().let { image ->
            File(context.cacheDir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
